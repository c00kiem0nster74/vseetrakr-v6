package com.example

import android.content.Context
import android.os.Parcel
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.chuangkevideo.bean.Movie
import com.example.autopilot.HeatVodLaunchActivity
import com.example.autopilot.HeatVodLauncher
import com.example.autopilot.UltraAutopilot
import com.example.autopilot.VSeeBoxIntentDispatcher
import com.example.autopilot.VSeeBoxNativeApp
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.MovieWatchProgressEntity
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.remote.GoogleAuthManager
import com.example.data.remote.LocalImportHttpServer
import com.example.data.remote.TraktAuthManager
import com.example.data.remote.TraktHubManager
import com.example.data.remote.UploadedWatchlistPayload
import com.example.data.repository.CloudProgressDoc
import com.example.data.repository.CloudWatchlistDoc
import com.example.data.repository.DataImportExportManager
import com.example.data.repository.DataTransferFormat
import com.example.data.repository.TimestampConflictResolver
import com.example.data.repository.WatchProgressRepository
import com.example.data.repository.WatchlistImportRepository
import com.example.diagnostics.DiagnosticLogExporter
import com.example.ember.EmberApi
import com.example.ember.EmberPairStatus
import com.example.ember.EmberSession
import com.example.ember.WovbAuthTokenExtractor
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BackendInfrastructureRobolectricTest {

    private lateinit var context: Context
    private lateinit var prefs: com.example.data.local.UserPreferencesDataStore
    private lateinit var db: VSeeTrakrDatabase
    private lateinit var watchProgressRepo: WatchProgressRepository
    private lateinit var importRepo: WatchlistImportRepository
    private lateinit var transferManager: DataImportExportManager

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        prefs = com.example.data.local.UserPreferencesDataStore(context)
        runBlocking { prefs.clearAll() }
        db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        watchProgressRepo = WatchProgressRepository(db.watchProgressDao(), prefs)
        importRepo = WatchlistImportRepository(
            watchlistDao = db.syncedWatchlistDao(),
            watchProgressRepo = watchProgressRepo
        )
        transferManager = DataImportExportManager(db, importRepo)
        StartupCrashStore.clearAllCrashes(context)
    }

    @After
    fun tearDown() {
        db.close()
        StartupCrashStore.clearAllCrashes(context)
    }

    // ── 1. GOOGLE AUTH DEVICE FLOW + QR CODE GENERATION ─────────────────────

    @Test
    fun googleDeviceCode_parsesAndGeneratesScannableQrBitmap() {
        val json = """
            {
              "device_code": "dev_code_12345",
              "user_code": "ABCD-EFGH",
              "verification_url": "https://www.google.com/device",
              "expires_in": 1800,
              "interval": 5
            }
        """.trimIndent()
        val parsed = GoogleAuthManager.parseDeviceCodeResponse(json)
        assertNotNull(parsed)
        assertEquals("ABCD-EFGH", parsed!!.userCode)
        assertEquals("https://www.google.com/device?user_code=ABCD-EFGH", parsed.verificationUrlComplete)

        val qrBitmap = parsed.generateQrBitmap(sizePx = 256)
        assertNotNull(qrBitmap)
        assertEquals(256, qrBitmap!!.width)
        assertEquals(256, qrBitmap.height)
    }

    // ── 2. FIRESTORE BIDIRECTIONAL TIMESTAMP CONFLICT RESOLUTION ────────────

    @Test
    fun firestoreBidirectionalSync_resolvesWatchlistsAndProgressByLatestTimestamp() {
        val localLists = listOf(
            CloudWatchlistDoc(watchlistId = "wl_local_newer", name = "Local Newer", updatedAtMs = 2000L),
            CloudWatchlistDoc(watchlistId = "wl_remote_newer", name = "Stale Local", updatedAtMs = 1000L),
            CloudWatchlistDoc(watchlistId = "wl_same", name = "Unchanged", updatedAtMs = 1500L),
            CloudWatchlistDoc(watchlistId = "wl_local_only", name = "Local Only", updatedAtMs = 500L)
        )
        val remoteLists = listOf(
            CloudWatchlistDoc(watchlistId = "wl_local_newer", name = "Stale Cloud", updatedAtMs = 1000L),
            CloudWatchlistDoc(watchlistId = "wl_remote_newer", name = "Cloud Newer", updatedAtMs = 3000L),
            CloudWatchlistDoc(watchlistId = "wl_same", name = "Unchanged", updatedAtMs = 1500L),
            CloudWatchlistDoc(watchlistId = "wl_remote_only", name = "Cloud Only", updatedAtMs = 900L)
        )

        val wlPlan = TimestampConflictResolver.resolveByTimestamp(
            localItems = localLists,
            remoteItems = remoteLists,
            keySelector = { it.watchlistId },
            updatedAtSelector = { it.updatedAtMs }
        )
        assertEquals(setOf("wl_local_newer", "wl_local_only"), wlPlan.toPushToCloud.map { it.watchlistId }.toSet())
        assertEquals(setOf("wl_remote_newer", "wl_remote_only"), wlPlan.toApplyLocally.map { it.watchlistId }.toSet())
        assertEquals(1, wlPlan.unchangedCount)
        assertEquals(2, wlPlan.conflictsResolvedCount)

        val localProg = listOf(
            CloudProgressDoc(mediaKey = "movie_1", mediaType = "MOVIE", progress = 0.95f, isWatched = true, updatedAtMs = 5000L),
            CloudProgressDoc(mediaKey = "tv_2", mediaType = "SHOW", progress = 0.40f, updatedAtMs = 1000L)
        )
        val remoteProg = listOf(
            CloudProgressDoc(mediaKey = "movie_1", mediaType = "MOVIE", progress = 0.50f, isWatched = false, updatedAtMs = 4000L),
            CloudProgressDoc(mediaKey = "tv_2", mediaType = "SHOW", progress = 0.80f, updatedAtMs = 6000L)
        )
        val progPlan = TimestampConflictResolver.resolveByTimestamp(
            localItems = localProg,
            remoteItems = remoteProg,
            keySelector = { it.mediaKey },
            updatedAtSelector = { it.updatedAtMs }
        )
        assertEquals(listOf("movie_1"), progPlan.toPushToCloud.map { it.mediaKey })
        assertEquals(listOf("tv_2"), progPlan.toApplyLocally.map { it.mediaKey })
        assertEquals(2, progPlan.conflictsResolvedCount)
    }

    // ── 3. TRAKT VIP CUSTOM LISTS & 21-DAY CALENDAR (-14 TO +7 DAYS) ────────

    @Test
    fun traktVip_fetches21DayCalendarWindowAndVipCustomLists(): Unit = runBlocking {
        val capturedPaths = mutableListOf<String>()
        val stubServer = startStubHttpServer { method, path ->
            capturedPaths.add("$method $path")
            when {
                path.startsWith("/calendars/my/shows/2026-06-01/21") -> 200 to """
                    [
                      {
                        "first_aired": "2026-06-05T02:00:00.000Z",
                        "episode": {"season": 2, "number": 3, "title": "Catchup Ep", "runtime": 50},
                        "show": {"title": "Severance", "ids": {"trakt": 100, "tmdb": 95396, "imdb": "tt11280740"}}
                      },
                      {
                        "first_aired": "2026-06-20T02:00:00.000Z",
                        "episode": {"season": 2, "number": 4, "title": "Upcoming Ep", "runtime": 48},
                        "show": {"title": "Severance", "ids": {"trakt": 100, "tmdb": 95396, "imdb": "tt11280740"}}
                      }
                    ]
                """.trimIndent()
                path.startsWith("/calendars/my/movies/2026-06-01/21") -> 200 to """
                    [
                      {
                        "released": "2026-06-15",
                        "movie": {"title": "Dune Messiah", "runtime": 150, "ids": {"trakt": 200, "tmdb": 555, "imdb": "tt9999999"}}
                      }
                    ]
                """.trimIndent()
                path == "/users/settings" -> 200 to """
                    {"user":{"username":"vipuser","vip":true},"limits":{"list":{"count":100,"item_count":10000}}}
                """.trimIndent()
                path == "/users/me/lists" && method == "GET" -> 200 to """
                    [
                      {"name":"Sci-Fi VIP","description":"Top picks","privacy":"private","updated_at":"2026-06-10T00:00:00Z","ids":{"trakt":42,"slug":"sci-fi-vip"}}
                    ]
                """.trimIndent()
                path.startsWith("/users/me/lists/sci-fi-vip/items") && method == "GET" -> 200 to """
                    [
                      {"type":"movie","movie":{"title":"Interstellar","year":2014,"ids":{"trakt":1,"tmdb":157336,"imdb":"tt0816692"}}}
                    ]
                """.trimIndent()
                path == "/users/me/lists/sci-fi-vip" && method == "PUT" -> 200 to """{"name":"Sci-Fi Renamed"}"""
                else -> 404 to "{}"
            }
        }
        try {
            prefs.saveTraktTokens(
                accessToken = "test_trakt_token",
                refreshToken = "test_trakt_refresh",
                expiresAtSec = (System.currentTimeMillis() / 1000L) + 3600L
            )
            prefs.setTraktSyncEnabled(true)

            val authManager = TraktAuthManager(
                prefs = prefs,
                apiBaseUrl = "http://127.0.0.1:${stubServer.localPort}",
                clientIdProvider = { "test_client_id" },
                clientSecretProvider = { "test_secret" }
            )
            val hub = TraktHubManager(
                authManager = authManager,
                apiBaseUrl = "http://127.0.0.1:${stubServer.localPort}"
            )

            // today = 2026-06-15 -> -14 days = 2026-06-01, +7 days = 2026-06-22, 21-day window
            val cal = hub.fetchCalendar21Days(todayIso = "2026-06-15", includeMovies = true)
            assertEquals(3, cal.size)
            assertTrue(capturedPaths.any { it.startsWith("GET /calendars/my/shows/2026-06-01/21") })
            assertTrue(capturedPaths.any { it.startsWith("GET /calendars/my/movies/2026-06-01/21") })
            assertTrue(cal.first { it.episodeTitle == "Catchup Ep" }.isReleased)
            assertTrue(cal.first { it.title == "Dune Messiah" }.isReleased)
            assertFalse(cal.first { it.episodeTitle == "Upcoming Ep" }.isReleased)

            val caps = hub.fetchVipCapabilities()
            assertTrue(caps.isVip)
            assertEquals(100, caps.maxCustomLists)

            val vipLists = hub.fetchVipListsWithItems()
            assertEquals(1, vipLists.size)
            assertTrue(vipLists.first().isVipList)
            assertEquals("Sci-Fi VIP", vipLists.first().name)
            assertEquals("Interstellar", vipLists.first().items.first().title)

            assertTrue(hub.updateCustomList("sci-fi-vip", name = "Sci-Fi Renamed", privacy = "private"))
        } finally {
            stubServer.close()
        }
    }

    // ── 4. MULTI-SOURCE IMPORTER/EXPORTER + AUTO-EXPORT-BEFORE-DELETE ───────

    @Test
    fun dataImportExportManager_roundTripsAll5SourcesAndExecutesAutoBackupBeforeDelete(): Unit = runBlocking {
        val sampleItems = listOf(
            SyncedWatchlistItemEntity(
                entryKey = "wl_1__movie_157336",
                watchlistId = "wl_1",
                mediaKey = "movie_157336",
                mediaType = "movie",
                title = "Interstellar",
                year = 2014,
                tmdbId = 157336,
                traktId = 102156,
                imdbId = "tt0816692",
                rating = 8.7,
                position = 0
            ),
            SyncedWatchlistItemEntity(
                entryKey = "wl_1__tv_1396",
                watchlistId = "wl_1",
                mediaKey = "tv_1396",
                mediaType = "show",
                title = "Breaking Bad",
                year = 2008,
                tmdbId = 1396,
                traktId = 1388,
                imdbId = "tt0903747",
                rating = 9.5,
                position = 1
            )
        )

        // Verify export + import round-trip for every single supported format
        for (fmt in DataTransferFormat.entries) {
            val exported = transferManager.exportWatchlistItems("wl_1", "Master Queue", sampleItems, fmt)
            assertEquals(2, exported.itemCount)
            assertTrue("Export content for ${fmt.key} must not be blank", exported.content.isNotBlank())

            val detected = transferManager.detectFormat(exported.content, exported.fileName, sourceHint = "auto")
            assertEquals("Auto-detect failed for ${fmt.key}", fmt, detected)

            val preview = transferManager.previewImport(exported.content, format = fmt, fileName = exported.fileName)
            assertEquals("Round-trip item count mismatch for ${fmt.key}", 2, preview.uniqueItems.size)
            assertTrue(preview.uniqueItems.any { it.title == "Interstellar" })
            assertTrue(preview.uniqueItems.any { it.title == "Breaking Bad" })
        }

        // Seed Room DB with watchlist + progress and trigger auto-export-before-delete hook
        db.syncedWatchlistDao().upsertWatchlist(
            SyncedWatchlistEntity(watchlistId = "wl_1", name = "Master Queue", itemCount = 2)
        )
        db.syncedWatchlistDao().upsertWatchlistItems(sampleItems)
        db.watchProgressDao().upsertMovieProgress(
            MovieWatchProgressEntity(mediaKey = "movie_157336", tmdbId = 157336, title = "Interstellar", progress = 0.92f, isWatched = true)
        )
        db.watchProgressDao().upsertEpisode(
            EpisodeWatchProgressEntity(
                episodeKey = "tv_1396_s1_e1",
                showMediaKey = "tv_1396",
                seasonNumber = 1,
                episodeNumber = 1,
                title = "Pilot",
                airDate = "2008-01-20",
                progress = 1.0f,
                isWatched = true
            )
        )

        val clearResult = transferManager.clearAllLocalDataWithAutoBackup(context, db, reason = "test_wipe")
        assertTrue(clearResult.cleared)
        assertTrue(clearResult.backup.success)
        assertEquals(1, clearResult.backup.watchlistCount)
        assertEquals(2, clearResult.backup.itemCount)
        assertEquals(1, clearResult.backup.movieProgressCount)
        assertEquals(1, clearResult.backup.episodeProgressCount)

        val backupFile = clearResult.backup.backupFile
        assertNotNull(backupFile)
        assertTrue(backupFile!!.exists())
        val backupContent = backupFile.readText()
        assertTrue(backupContent.contains("auto_export_before_delete"))
        assertTrue(backupContent.contains("Interstellar"))
        assertTrue(backupContent.contains("Breaking Bad"))

        // Confirm tables were wiped AFTER backup was created
        assertEquals(0, db.syncedWatchlistDao().getAllWatchlists().size)
        assertEquals(0, db.watchProgressDao().getAllMovieProgress().size)
        assertEquals(0, db.watchProgressDao().getAllEpisodes().size)
        backupFile.delete()
    }

    // ── 5. LOCAL HTTP SERVER (PORT 8080 ARCHITECTURE + PIN + MULTI-FORMAT) ──

    @Test
    fun localImportHttpServer_enforcesPinAndServesDynamicMultiFormatExport() {
        val received = AtomicReference<UploadedWatchlistPayload?>()
        val latch = CountDownLatch(1)
        val server = LocalImportHttpServer(
            requestedPort = 0, // ephemeral loopback port in unit tests; DEFAULT_PORT == 8080
            pinGenerator = { "4829" },
            onPayloadReceived = {
                received.set(it)
                latch.countDown()
            }
        )
        assertEquals(8080, LocalImportHttpServer.DEFAULT_PORT)
        server.setDynamicExportProvider { fmt ->
            val artifact = transferManager.exportWatchlistItems(
                watchlistId = "wl_lan",
                watchlistName = "LAN List",
                items = listOf(
                    SyncedWatchlistItemEntity(
                        entryKey = "wl_lan__movie_603",
                        watchlistId = "wl_lan",
                        mediaKey = "movie_603",
                        mediaType = "movie",
                        title = "The Matrix",
                        year = 1999,
                        tmdbId = 603,
                        imdbId = "tt0133093"
                    )
                ),
                format = DataTransferFormat.fromKey(fmt) ?: DataTransferFormat.CUSTOM_JSON
            )
            artifact.toServerPayload()
        }

        val state = server.start()
        assertTrue(state.isRunning)
        val client = OkHttpClient()
        try {
            val base = "http://127.0.0.1:${state.port}"

            // Wrong PIN must be rejected with 403
            val badExport = client.newCall(Request.Builder().url("$base/export?pin=0000&format=trakt_json").get().build()).execute()
            assertEquals(403, badExport.code)
            badExport.close()

            // Valid PIN + format returns Trakt JSON
            val okExport = client.newCall(Request.Builder().url("$base/export?pin=4829&format=trakt_json").get().build()).execute()
            assertEquals(200, okExport.code)
            val body = okExport.body?.string().orEmpty()
            assertTrue(body.contains("\"trakt_json\""))
            assertTrue(body.contains("The Matrix"))
            okExport.close()

            // Upload with valid PIN & XSS filename is escaped in response HTML
            val uploadReq = Request.Builder()
                .url("$base/upload?pin=4829&source=imdb&filename=%3Cscript%3E.csv")
                .post("Const,Title,Year\ntt0133093,The Matrix,1999".toRequestBody("text/csv".toMediaType()))
                .build()
            val uploadResp = client.newCall(uploadReq).execute()
            assertEquals(200, uploadResp.code)
            val uploadHtml = uploadResp.body?.string().orEmpty()
            assertFalse(uploadHtml.contains("<script>"))
            uploadResp.close()

            assertTrue(latch.await(3, TimeUnit.SECONDS))
            assertEquals("imdb", received.get()?.sourceHint)
            assertTrue(received.get()?.content?.contains("tt0133093") == true)
        } finally {
            server.stop()
        }
    }

    // ── 6. VSEEBOX AUTOPILOT, PARCELABLE MOVIE & WOVB BEARER EXTRACTION ─────

    @Test
    fun vseeBoxInternals_buildsDeepIntentsForAllNativeAppsAndRoundTripsMovieParcel(): Unit = runBlocking {
        // Verify all 4 required packages + Heat VOD are mapped cleanly
        assertEquals("com.google.heatvodultra", VSeeBoxNativeApp.VOD_ULTRA.packageName)
        assertEquals("com.google.heatlive", VSeeBoxNativeApp.HEAT_LIVE.packageName)
        assertEquals("com.google.liveultra", VSeeBoxNativeApp.LIVE_ULTRA.packageName)
        assertEquals("com.google.liveultraplus", VSeeBoxNativeApp.LIVE_ULTRA_PLUS.packageName)
        assertEquals("com.google.heatvodultra", UltraAutopilot.PACKAGE_NAME)

        val vodIntent = VSeeBoxIntentDispatcher.buildVodUltraDeepIntent(
            context = context,
            title = "Severance (2022)",
            seasonNumber = 2,
            episodeNumber = 1,
            autoPlay = true
        )
        assertEquals("com.google.heatvodultra", vodIntent.component?.packageName)
        assertEquals(2, vodIntent.getIntExtra(VSeeBoxIntentDispatcher.EXTRA_VSEE_SEASON, -1))
        assertEquals(1, vodIntent.getIntExtra(VSeeBoxIntentDispatcher.EXTRA_VSEE_EPISODE, -1))

        listOf(VSeeBoxNativeApp.HEAT_LIVE, VSeeBoxNativeApp.LIVE_ULTRA, VSeeBoxNativeApp.LIVE_ULTRA_PLUS).forEach { liveApp ->
            val liveIntent = VSeeBoxIntentDispatcher.buildLiveChannelDeepIntent(context, liveApp, 104, "ESPN")
            assertEquals(liveApp.packageName, liveIntent.component?.packageName)
            assertEquals(104, liveIntent.getIntExtra(VSeeBoxIntentDispatcher.EXTRA_VSEE_CHANNEL_NUMBER, -1))
            assertEquals("ESPN", liveIntent.getStringExtra(VSeeBoxIntentDispatcher.EXTRA_VSEE_CHANNEL_NAME))
        }

        val trampoline = HeatVodLauncher.buildTrampolineIntent(
            context = context,
            targetApp = VSeeBoxNativeApp.VOD_ULTRA,
            title = "Andor",
            isShow = true,
            year = 2022
        )
        assertEquals(HeatVodLaunchActivity::class.java.name, trampoline.component?.className)
        assertEquals("com.google.heatvodultra", trampoline.getStringExtra(HeatVodLaunchActivity.EXTRA_TARGET_PACKAGE))

        // Parcelable round-trip for com.chuangkevideo.bean.Movie
        val original = Movie().apply {
            contentId = "998877"
            titleEn = "Dune: Part Two"
            type = 1
            releaseYear = 2024
            seriesId = "series_1"
            seasonIndex = 2
            episodeIndex = 5
            scoreDouble = 8.9
        }
        val parcel = Parcel.obtain()
        try {
            original.writeToParcel(parcel, 0)
            parcel.setDataPosition(0)
            val restored = Movie.CREATOR.createFromParcel(parcel)
            assertEquals("998877", restored.contentId)
            assertEquals("Dune: Part Two", restored.titleEn)
            assertEquals(1, restored.type)
            assertEquals(2024, restored.releaseYear)
            assertEquals("series_1", restored.seriesId)
            assertEquals(2, restored.seasonIndex)
            assertEquals(5, restored.episodeIndex)
            assertEquals(8.9, restored.scoreDouble, 0.001)
        } finally {
            parcel.recycle()
        }

        // Bearer wovb_ token extraction from POST /api/tv/pair and /claim
        val extractedFromJson = WovbAuthTokenExtractor.extractToken("""{"token":"Bearer wovb_live_abc123456789","email":"tv@example.com"}""")
        assertEquals("wovb_live_abc123456789", extractedFromJson)
        assertTrue(WovbAuthTokenExtractor.isValidWovbToken(extractedFromJson))
        assertEquals("Bearer wovb_live_abc123456789", WovbAuthTokenExtractor.formatBearerHeader(extractedFromJson))
        assertNull(WovbAuthTokenExtractor.extractToken("""{"token":"bad"}"""))

        val emberStub = startStubHttpServer { _, path ->
            when (path) {
                "/api/tv/pair" -> 200 to """{"code":"TV99","secret":"sec_123","url":"https://watchonvseebox.com/pair","expiresIn":300}"""
                "/api/tv/pair/claim" -> 200 to """{"token":"wovb_claimed_9876543210","email":"livingroom@vsee.tv"}"""
                else -> 404 to "{}"
            }
        }
        try {
            val session = EmberSession(context).also { it.clearAccount() }
            val api = EmberApi(session = session, baseUrl = "http://127.0.0.1:${emberStub.localPort}")
            val pairing = api.startPairing()
            assertEquals("TV99", pairing.code)
            val status = api.checkPairing(pairing)
            assertTrue(status is EmberPairStatus.SignedIn)
            assertEquals("wovb_claimed_9876543210", session.token)
            assertTrue(session.hasWovbToken)
        } finally {
            emberStub.close()
        }
    }

    // ── 7. STARTUP CRASH STORE & DIAGNOSTIC LOG EXPORTER ────────────────────

    @Test
    fun crashStoreAndDiagnosticExporter_persistCrashesRedactSecretsAndExportQrAndFile(): Unit = runBlocking {
        val secretCrash = IllegalStateException(
            "Auth failed with Bearer wovb_super_secret_token_999 and ya29.secretOauthToken123"
        )
        StartupCrashStore.recordException(
            context = context,
            threadName = "main",
            throwable = secretCrash,
            fatal = true
        )

        val lastCrash = StartupCrashStore.readLastCrash(context)
        assertNotNull(lastCrash)
        assertFalse("Last crash must redact wovb token", lastCrash!!.contains("wovb_super_secret_token_999"))
        assertFalse("Last crash must redact ya29 token", lastCrash.contains("ya29.secretOauthToken123"))

        val allCrashes = StartupCrashStore.readAllCrashes(context)
        assertEquals(1, allCrashes.size)
        assertEquals("java.lang.IllegalStateException", allCrashes.first().exceptionClass)

        val exporter = DiagnosticLogExporter(
            context = context,
            dbProvider = { db }
        )
        val result = exporter.exportAll(asJson = false, qrSizePx = 320, traktConnected = true, traktVip = true)

        assertTrue(result.qrPayload.length <= DiagnosticLogExporter.MAX_QR_PAYLOAD_CHARS)
        assertTrue(result.qrPayload.contains("trakt=true(vip=true)"))
        assertFalse(result.qrPayload.contains("wovb_super_secret_token_999"))
        assertNotNull(result.qrBitmap)
        assertEquals(320, result.qrBitmap!!.width)

        val exportedFile = result.exportedFile
        assertNotNull(exportedFile)
        assertTrue(exportedFile!!.exists())
        val text = exportedFile.readText()
        assertTrue(text.contains("vSeeTrakr Diagnostic Report"))
        assertTrue(text.contains("IllegalStateException"))
        assertFalse(text.contains("wovb_super_secret_token_999"))
        assertFalse(text.contains("ya29.secretOauthToken123"))
        exportedFile.delete()
    }

    // ── TEST HELPER: LOOPBACK HTTP STUB ─────────────────────────────────────

    private fun startStubHttpServer(handler: (method: String, path: String) -> Pair<Int, String>): ServerSocket {
        val server = ServerSocket(0)
        thread(isDaemon = true) {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                thread(isDaemon = true) {
                    socket.use { client ->
                        runCatching {
                            val reader = BufferedReader(InputStreamReader(client.getInputStream(), StandardCharsets.UTF_8))
                            val reqLine = reader.readLine() ?: return@runCatching
                            val parts = reqLine.split(" ")
                            val method = parts.getOrNull(0) ?: "GET"
                            val path = parts.getOrNull(1) ?: "/"
                            var contentLength = 0
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                                }
                            }
                            if (contentLength > 0) {
                                val buf = CharArray(contentLength)
                                reader.read(buf, 0, contentLength)
                            }
                            val (status, body) = handler(method, path)
                            val bytes = body.toByteArray(StandardCharsets.UTF_8)
                            val header = "HTTP/1.1 $status OK\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
                            client.getOutputStream().write(header.toByteArray(StandardCharsets.UTF_8))
                            client.getOutputStream().write(bytes)
                            client.getOutputStream().flush()
                        }
                    }
                }
            }
        }
        return server
    }
}
