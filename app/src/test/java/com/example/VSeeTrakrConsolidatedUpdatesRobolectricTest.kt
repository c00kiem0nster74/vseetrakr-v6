package com.example

import android.content.Context
import android.content.Intent
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyPress
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.requestFocus
import com.example.ui.components.TvClickOnlyOutlinedTextField
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserProfileEntity
import com.example.data.remote.GoogleDriveAvatarResult
import com.example.data.remote.GoogleDriveBackupManager
import com.example.data.remote.GoogleDriveExportResult
import com.example.data.remote.GoogleDriveImportResult
import com.example.data.remote.LocalImportHttpServer
import com.example.data.remote.LocalImportServerState
import com.example.data.repository.CatalogPaginationManager
import com.example.data.repository.CuratedDiscoverItem
import com.example.data.repository.DiscoverCategory
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.ember.CombinedWatchlistDefinition
import com.example.ember.CombinedWatchlistEngine
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberSearchResponse
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.VoiceSearchHelper
import com.example.ember.ui.CalendarWeekEngine
import com.example.ember.ui.ClearFiltersConfirmDialog
import com.example.ember.ui.EmberDiscoverScreen
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.EmberSharedTopBar
import com.example.ember.ui.EpisodeRowFocusGoldOverlay
import com.example.ember.ui.ManageListsOverlay
import com.example.ember.ui.NaboFocusedHeroBanner
import com.example.ember.ui.ProfileEditorDialog
import com.example.ember.ui.groupAvailableWatchlistsBySource
import com.example.model.CalendarEntry
import com.example.model.MediaType
import com.example.ui.components.TvLongPressKeyGate
import com.example.ui.components.computeRowStartIndexForPinning
import com.example.ui.components.shouldPinPosterItemToTop
import com.example.ui.theme.TrakrDropdownOption
import com.example.ui.theme.TrakrDropdownSelector
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w1280dp-h720dp-tvdpi")
class VSeeTrakrConsolidatedUpdatesRobolectricTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun sampleCard(
        key: String,
        title: String,
        type: String = "movie",
        availableOnVseeBox: Boolean = false
    ) = EmberCard(
        key = key,
        type = type,
        title = title,
        year = 2025,
        availableOnVseeBox = availableOnVseeBox
    )

    @Test
    fun vodAvailabilityGate_excludesUnmatchedBrowseTitles_andExemptsUpcoming() {
        val available = sampleCard("movie/10", "Matched Movie", availableOnVseeBox = false)
        val missing = sampleCard("movie/20", "Not On Box", availableOnVseeBox = false)
        val index = VSeeBoxCatalogCrossReferencer.buildIndex(
            listOf(available.copy(availableOnVseeBox = true))
        )

        val gated = VSeeBoxCatalogCrossReferencer.applyBrowseVodAvailabilityGate(
            cards = listOf(available, missing),
            index = index,
            isExemptWindow = false
        )
        assertEquals(1, gated.size)
        assertEquals("movie/10", gated.first().key)
        assertTrue(gated.first().availableOnVseeBox)

        val exempt = VSeeBoxCatalogCrossReferencer.applyBrowseVodAvailabilityGate(
            cards = listOf(available, missing),
            index = index,
            isExemptWindow = true
        )
        assertEquals(2, exempt.size)
    }

    @Test
    fun catalogPaginationManager_initial50AndRowAligned10Rows() = runBlocking {
        val manager = CatalogPaginationManager()
        assertEquals(50, CatalogPaginationManager.DEFAULT_INITIAL_SIZE)
        assertEquals(10, CatalogPaginationManager.DEFAULT_LOAD_MORE_ROWS)
        assertEquals(50, manager.chunkSize)

        // Row-aligned 10 full rows math: fills trailing partial row + 10 full rows
        assertEquals(114, CatalogPaginationManager.computeNextRowAlignedCount(currentCount = 50, columns = 6))
        assertEquals(64, CatalogPaginationManager.computeLoadMoreIncrement(currentCount = 50, columns = 6))
        assertEquals(0, CatalogPaginationManager.computeNextRowAlignedCount(50, 6) % 6)
        assertEquals(100, CatalogPaginationManager.computeNextRowAlignedCount(currentCount = 50, columns = 5))
        assertEquals(50, CatalogPaginationManager.computeLoadMoreIncrement(currentCount = 50, columns = 5))

        // Large catalog: loads 50 initially, then appends 64 to reach 114 (6-column full lower-right slot)
        val allCards = (1..140).map { idx ->
            sampleCard("movie/$idx", "Movie $idx", type = "movie", availableOnVseeBox = true)
        }
        val first = manager.loadInitialChunk(
            mediaType = "movie",
            hideCam = true
        ) { page ->
            val start = (page - 1) * 20
            val slice = allCards.drop(start).take(20)
            EmberSearchResponse(
                total = allCards.size,
                page = page,
                per = 20,
                results = slice
            )
        }
        assertEquals(50, first.cards.size)
        assertTrue(first.hasMore)

        val increment = CatalogPaginationManager.computeLoadMoreIncrement(first.cards.size, columns = 6)
        val second = manager.loadNextChunk(
            mediaType = "movie",
            hideCam = true,
            incrementCount = increment
        ) { page ->
            val start = (page - 1) * 20
            val slice = allCards.drop(start).take(20)
            EmberSearchResponse(
                total = allCards.size,
                page = page,
                per = 20,
                results = slice
            )
        }
        assertEquals(114, second.cards.size)
        assertTrue(second.hasMore)

        // Small catalog (< 50): loads all available
        val smallManager = CatalogPaginationManager()
        val smallCards = (1..18).map { idx ->
            sampleCard("show/$idx", "Show $idx", type = "show", availableOnVseeBox = true)
        }
        val smallInitial = smallManager.loadInitialChunk(
            mediaType = "show",
            hideCam = true
        ) { page ->
            val start = (page - 1) * 20
            EmberSearchResponse(
                total = smallCards.size,
                page = page,
                per = 20,
                results = smallCards.drop(start).take(20)
            )
        }
        assertEquals(18, smallInitial.cards.size)
        assertFalse(smallInitial.hasMore)
    }

    @Test
    fun builtinRails_canonicalizeUnifiedComingSoonPopularTopRated() {
        assertEquals(
            HomeRailConfigItem.BUILTIN_COMING_SOON,
            HomeRailConfigItem.canonicalizeRailId(HomeRailConfigItem.BUILTIN_UPCOMING_MOVIES)
        )
        assertEquals(
            HomeRailConfigItem.BUILTIN_COMING_SOON,
            HomeRailConfigItem.canonicalizeRailId(HomeRailConfigItem.BUILTIN_UPCOMING_TV_SHOWS)
        )
        assertEquals(
            HomeRailConfigItem.BUILTIN_POPULAR_NOW,
            HomeRailConfigItem.canonicalizeRailId(HomeRailConfigItem.BUILTIN_POPULAR_MOVIES)
        )
        assertEquals(
            HomeRailConfigItem.BUILTIN_POPULAR_NOW,
            HomeRailConfigItem.canonicalizeRailId(HomeRailConfigItem.BUILTIN_POPULAR_TV)
        )
        assertEquals(
            HomeRailConfigItem.BUILTIN_TOP_RATED,
            HomeRailConfigItem.canonicalizeRailId(HomeRailConfigItem.BUILTIN_TOP_RATED_MOVIES)
        )
        assertEquals(
            HomeRailConfigItem.BUILTIN_TOP_RATED,
            HomeRailConfigItem.canonicalizeRailId(HomeRailConfigItem.BUILTIN_TOP_RATED_TV)
        )
    }

    @Test
    fun combinedWatchlist_usesCombinedSource_provenance_andGuardsReadOnlySources() {
        assertEquals("COMBINED", CombinedWatchlistDefinition.SOURCE_COMBINED)
        val label = CombinedWatchlistEngine.formatProvenanceLabel(
            memberListIds = listOf("local_a", "vsee_b"),
            namesById = mapOf("local_a" to "Favorites", "vsee_b" to "Weekend"),
            defaultSourceListId = "local_a"
        )
        assertTrue(label.contains("COMBINED"))
        assertTrue(label.contains("Favorites"))
        assertTrue(label.contains("Weekend"))
        assertTrue(label.contains("Default: Favorites"))

        assertTrue(
            CombinedWatchlistEngine.isGuardedReadOnlySource(
                watchlistId = HomeRailConfigItem.BUILTIN_TOP_RATED,
                isTraktActive = false
            )
        )
        assertTrue(
            CombinedWatchlistEngine.isGuardedReadOnlySource(
                watchlistId = "trakt_watchlist",
                isTraktActive = false
            )
        )
        assertFalse(
            CombinedWatchlistEngine.isGuardedReadOnlySource(
                watchlistId = "local_custom_1",
                isTraktActive = false
            )
        )

        val def = CombinedWatchlistDefinition(
            id = "combined_1",
            name = "All Favorites",
            memberListIds = listOf("local_a", "vsee_b"),
            defaultSourceListId = "local_a"
        )
        assertEquals(
            "local_a",
            CombinedWatchlistEngine.resolveTargetSourceListId(def, setOf("local_a", "vsee_b"))
        )
        assertNull(
            CombinedWatchlistEngine.resolveTargetSourceListId(def, setOf("vsee_b"))
        )
    }

    @Test
    fun availableWatchlists_groupedBySource() {
        val rails = listOf(
            HomeRailConfigItem(HomeRailConfigItem.BUILTIN_COMING_SOON, "Coming Soon", "Curated", "curated", 10, isEnabled = false),
            HomeRailConfigItem("local_1", "My Local List", "Local", "local", 5, isEnabled = false),
            HomeRailConfigItem("combined_1", "Combined Mix", "COMBINED", "COMBINED", 12, isEnabled = false),
            HomeRailConfigItem("trakt_1", "Trakt Queue", "Trakt", "trakt", 8, isEnabled = false)
        )
        val groups = groupAvailableWatchlistsBySource(rails)
        assertEquals(4, groups.size)
        assertTrue(groups.any { it.sourceKey == "curated" && it.rails.size == 1 })
        assertTrue(groups.any { it.sourceKey == "local" && it.rails.size == 1 })
        assertTrue(groups.any { it.sourceKey == "combined" && it.rails.size == 1 })
        assertTrue(groups.any { it.sourceKey == "trakt" && it.rails.size == 1 })
    }

    @Test
    fun googleDriveBackupManager_fallsBackToQrWhenUnauthenticated() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = GoogleDriveBackupManager(
            context = context,
            tokenProvider = { null }
        )
        val exportResult = manager.exportTextFile(
            accountEmail = null,
            fileName = "vseetrakr_test.json",
            mimeType = "application/json",
            content = "{}"
        )
        assertTrue(exportResult is GoogleDriveExportResult.FallbackToQr)

        val importResult = manager.importLatestWatchlistBackup(accountEmail = null)
        assertTrue(importResult is GoogleDriveImportResult.FallbackToQr)

        val avatarResult = manager.importLatestAvatarImage(accountEmail = null, profileId = "prof_main")
        assertTrue(avatarResult is GoogleDriveAvatarResult.FallbackToQr)
    }

    @Test
    fun localImportHttpServer_servesAvatarPageAndAcceptsPinProtectedUpload() {
        var uploadedProfileId: String? = null
        var uploadedBytesCount = 0
        val server = LocalImportHttpServer(
            requestedPort = 0,
            onPayloadReceived = {},
            onAvatarUploaded = { profileId, bytes, _ ->
                uploadedProfileId = profileId
                uploadedBytesCount = bytes.size
            }
        )
        try {
            val state = server.start()
            assertTrue(state.isRunning)
            val avatarUrl = state.buildAvatarUploadUrl("prof_main")
            assertTrue(avatarUrl.contains("/avatar?pin=${state.pin}"))

            // 1. GET /avatar returns companion HTML upload page
            val getConn = (URL("http://127.0.0.1:${state.port}/avatar?pin=${state.pin}&profileId=prof_main").openConnection() as HttpURLConnection)
            getConn.connectTimeout = 3000
            getConn.readTimeout = 3000
            assertEquals(200, getConn.responseCode)
            val html = getConn.inputStream.bufferedReader().readText()
            assertTrue(html.contains("Profile Avatar"))
            getConn.disconnect()

            // 2. POST /avatar-upload with invalid PIN is rejected (403)
            val badConn = (URL("http://127.0.0.1:${state.port}/avatar-upload?pin=0000&profileId=prof_main").openConnection() as HttpURLConnection)
            badConn.requestMethod = "POST"
            badConn.doOutput = true
            badConn.setRequestProperty("Content-Type", "image/png")
            badConn.outputStream.use { it.write(byteArrayOf(1, 2, 3, 4)) }
            assertEquals(403, badConn.responseCode)
            badConn.disconnect()

            // 3. POST /avatar-upload with valid PIN delivers binary bytes
            val boundary = "TestAvatarBoundary42"
            val goodConn = (URL("http://127.0.0.1:${state.port}/avatar-upload?pin=${state.pin}&profileId=prof_main").openConnection() as HttpURLConnection)
            goodConn.requestMethod = "POST"
            goodConn.doOutput = true
            goodConn.setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            goodConn.outputStream.use { out ->
                val writer = OutputStreamWriter(out, Charsets.UTF_8)
                writer.write("--$boundary\r\n")
                writer.write("Content-Disposition: form-data; name=\"avatar\"; filename=\"face.png\"\r\n")
                writer.write("Content-Type: image/png\r\n\r\n")
                writer.flush()
                out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
                writer.write("\r\n--$boundary--\r\n")
                writer.flush()
            }
            assertEquals(200, goodConn.responseCode)
            goodConn.disconnect()

            assertEquals("prof_main", uploadedProfileId)
            assertEquals(8, uploadedBytesCount)
        } finally {
            server.stop()
        }
    }

    @Test
    fun longPressKeyGate_andPosterTopRowPinningMath() {
        val gate = TvLongPressKeyGate(holdThresholdMs = 450L)
        assertFalse(gate.shouldFireNow(nowMs = 1000L, repeatCount = 0))
        assertFalse(gate.shouldFireNow(nowMs = 1200L, repeatCount = 1))
        assertTrue(gate.shouldFireNow(nowMs = 1500L, repeatCount = 2))
        // Subsequent repeats during the same hold must not refire
        assertFalse(gate.shouldFireNow(nowMs = 1700L, repeatCount = 3))
        assertTrue(gate.onKeyUp())
        // Next quick tap is ignored
        assertFalse(gate.shouldFireNow(nowMs = 2000L, repeatCount = 0))
        assertFalse(gate.onKeyUp())

        assertTrue(shouldPinPosterItemToTop(itemTopOffset = -20, itemHeight = 200, viewportStartOffset = 0, viewportEndOffset = 500))
        assertTrue(shouldPinPosterItemToTop(itemTopOffset = 350, itemHeight = 200, viewportStartOffset = 0, viewportEndOffset = 500))
        assertFalse(shouldPinPosterItemToTop(itemTopOffset = 20, itemHeight = 200, viewportStartOffset = 0, viewportEndOffset = 500))

        assertEquals(0, computeRowStartIndexForPinning(itemIndex = 2, columns = 5))
        assertEquals(5, computeRowStartIndexForPinning(itemIndex = 7, columns = 5))
        assertEquals(10, computeRowStartIndexForPinning(itemIndex = 14, columns = 5))
    }

    @Test
    fun voiceSearchHelper_fallsBackToSystemDefaultWhenPreferredPackageMissing() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = VoiceSearchHelper.buildSpeechIntent(
            context = context,
            prompt = "Search",
            preferredPackage = "com.nonexistent.voice.app"
        )
        assertNull(intent.`package`)

        var launchedIntent: Intent? = null
        val launched = VoiceSearchHelper.launchWithFallback(
            context = context,
            prompt = "Search",
            preferredPackage = "com.nonexistent.voice.app",
            launcher = { launchedIntent = it }
        )
        assertTrue(launched)
        assertNotNull(launchedIntent)
        assertNull(launchedIntent?.`package`)
    }

    @Test
    fun composeUi_selectListManageChip_andNoLiteralImdbTextOnHero() {
        var manageClicked = false
        composeTestRule.setContent {
            VSeeTrakrTheme {
                androidx.compose.foundation.layout.Column {
                    TrakrDropdownSelector(
                        dialogTitle = "Select List",
                        selectedLabel = "Coming Soon (10)",
                        options = listOf(
                            TrakrDropdownOption("coming_soon", "Coming Soon", "10 titles")
                        ),
                        selectedId = "coming_soon",
                        onSelect = {},
                        triggerTestTag = "test_select_list_trigger",
                        dialogTestTag = "test_select_list_dialog",
                        secondaryActionLabel = "Manage",
                        secondaryActionTestTag = "select_list_manage_chip",
                        onSecondaryAction = { manageClicked = true }
                    )
                    NaboFocusedHeroBanner(
                        hero = FocusedMediaHeroUiModel(
                            cardKey = "show/83867",
                            title = "Andor",
                            isShow = true,
                            yearDisplay = "2022–2025",
                            contentRating = "TV-14",
                            runtimeDisplay = "48m",
                            imdbRating = "8.7",
                            description = "A thrilling rebellion begins."
                        )
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        // No literal "IMDb" string rendered in rating badge
        composeTestRule.onNodeWithText("IMDb", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithText("8.7", substring = true).assertIsDisplayed()

        // Open Select List modal and verify Manage chip is present and triggers callback
        composeTestRule.onNodeWithTag("test_select_list_trigger").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("select_list_manage_chip").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        assertTrue(manageClicked)
    }

    @Test
    fun composeUi_manageListsDeletePromptsToMoveTitles() {
        val listA = UnifiedWatchlistSummary(
            id = "local_a",
            cleanName = "Weekend Queue",
            rawName = "Weekend Queue",
            itemCount = 5,
            source = "local",
            isDeletable = true
        )
        val listB = UnifiedWatchlistSummary(
            id = "local_b",
            cleanName = "Archive",
            rawName = "Archive",
            itemCount = 3,
            source = "local",
            isDeletable = true
        )
        composeTestRule.setContent {
            VSeeTrakrTheme {
                ManageListsOverlay(
                    state = EmberUiState(
                        unifiedWatchlists = listOf(listA, listB)
                    ),
                    onClose = {},
                    onCreateList = {},
                    onExportWatchlist = { _, _ -> },
                    onDeleteWatchlist = { _, _, _ -> },
                    onPreviewTrakt = {},
                    onPreviewVseeBox = {},
                    onPreviewRawText = { _, _, _ -> },
                    onCommitImport = { _, _, _ -> },
                    onClearImportPreview = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("manage_list_delete_local_a").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Move titles to another watchlist before deleting?", substring = true)
            .assertIsDisplayed()
    }

    @Test
    fun composeUi_profileEditorDisplaysCustomAvatarOptions() {
        val profile = UserProfileEntity.defaultPrimaryProfile()
        composeTestRule.setContent {
            VSeeTrakrTheme {
                ProfileEditorDialog(
                    existingProfile = profile,
                    currentAvatarUrl = null,
                    googleAccountPhotoUrl = "https://example.com/photo.jpg",
                    importServerState = LocalImportServerState(
                        isRunning = true,
                        port = 8080,
                        url = "http://192.168.1.10:8080",
                        pin = "4321"
                    ),
                    onSave = { _, _, _, _, _, _ -> },
                    onDelete = null,
                    onDismiss = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("avatar_option_initials").assertIsDisplayed()
        composeTestRule.onNodeWithTag("avatar_option_google").assertIsDisplayed()
        composeTestRule.onNodeWithTag("avatar_option_linked_url").assertIsDisplayed()
        composeTestRule.onNodeWithTag("avatar_option_qr").assertIsDisplayed()
        composeTestRule.onNodeWithTag("avatar_option_drive").assertIsDisplayed()
    }

    @Test
    fun composeUi_sharedTopBarRendersWithoutStreamingNow() {
        composeTestRule.setContent {
            VSeeTrakrTheme {
                EmberSharedTopBar(
                    selectedMediaType = "movie",
                    onSelectMediaType = {},
                    filters = EmberFilters(type = "movie"),
                    onOpenTraktFilters = {},
                    isInlineAdvancedFiltersExpanded = false,
                    onToggleInlineAdvancedFilters = {},
                    onToggleSort = {},
                    onClearSort = {},
                    searchQuery = "",
                    onSearchQueryChange = {},
                    onVoiceMessage = {},
                    searchPlaceholder = "Search",
                    searchVoicePrompt = "Say a title",
                    onClearSearchWhenEmpty = {},
                    onRefresh = {},
                    onResetFilters = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ember_shared_top_bar").assertIsDisplayed()
        composeTestRule.onNodeWithText("Streaming Now", substring = true).assertDoesNotExist()
    }

    @Test
    fun calendarVodAvailabilityGate_enforcesVodAndPreservesExceptions() {
        val today = LocalDate.of(2026, 6, 10)
        val weekMonday = CalendarWeekEngine.mondayOf(today) // 2026-06-08

        val releasedNoVod = CalendarEntry(
            id = "e1",
            mediaKey = "movie_101",
            title = "Released Missing From Box",
            mediaType = MediaType.MOVIE,
            tmdbId = 101,
            airDate = "2026-06-09",
            isReleased = true
        )
        val releasedOnHeatVod = CalendarEntry(
            id = "e2",
            mediaKey = "movie_102",
            title = "Released On Heat VOD",
            mediaType = MediaType.MOVIE,
            tmdbId = 102,
            airDate = "2026-06-09",
            vodApps = listOf("heat_vod"),
            isReleased = true
        )
        val releasedRoomVodMatch = CalendarEntry(
            id = "e3",
            mediaKey = "tv_103",
            title = "Released Room VOD Match",
            mediaType = MediaType.SHOW,
            tmdbId = 103,
            seasonNumber = 1,
            episodeNumber = 2,
            airDate = "2026-06-10",
            isReleased = true
        )
        val upcomingFuture = CalendarEntry(
            id = "e4",
            mediaKey = "movie_104",
            title = "Upcoming Future Movie",
            mediaType = MediaType.MOVIE,
            tmdbId = 104,
            airDate = "2026-06-12",
            overview = "Full TMDB metadata preserved",
            isReleased = false
        )
        val inTheatreMovie = CalendarEntry(
            id = "e5",
            mediaKey = "movie_105",
            title = "In Theatre Release",
            mediaType = MediaType.MOVIE,
            tmdbId = 105,
            airDate = "2026-06-09",
            network = "In Theatres",
            isReleased = true
        )
        val watchlistSaved = CalendarEntry(
            id = "e6",
            mediaKey = "tv_106",
            title = "Saved Watchlist Show",
            mediaType = MediaType.SHOW,
            tmdbId = 106,
            seasonNumber = 2,
            episodeNumber = 1,
            airDate = "2026-06-09",
            isReleased = true
        )
        val continueWatchingSaved = CalendarEntry(
            id = "e7",
            mediaKey = "tv_107",
            title = "Continue Watching Show",
            mediaType = MediaType.SHOW,
            tmdbId = 107,
            seasonNumber = 3,
            episodeNumber = 4,
            airDate = "2026-06-09",
            isReleased = true
        )

        val allEntries = listOf(
            releasedNoVod,
            releasedOnHeatVod,
            releasedRoomVodMatch,
            upcomingFuture,
            inTheatreMovie,
            watchlistSaved,
            continueWatchingSaved
        )
        val filteredMovies = CalendarWeekEngine.filterForWeek(
            entries = allEntries,
            weekMonday = weekMonday,
            mediaTypeFilter = "movie",
            watchlistMediaKeys = setOf("tv_106"),
            enforceVodAvailabilityGate = true,
            roomVodAvailabilityKeys = setOf(103 to true),
            continueWatchingKeys = setOf("tv_107"),
            today = today
        )
        val filteredShows = CalendarWeekEngine.filterForWeek(
            entries = allEntries,
            weekMonday = weekMonday,
            mediaTypeFilter = "show",
            watchlistMediaKeys = setOf("tv_106"),
            enforceVodAvailabilityGate = true,
            roomVodAvailabilityKeys = setOf(103 to true),
            continueWatchingKeys = setOf("tv_107"),
            today = today
        )

        val keptIds = (filteredMovies + filteredShows).map { it.id }.toSet()
        assertFalse("Released item missing from Heat VOD / VOD Ultra must be excluded", "e1" in keptIds)
        assertTrue("Released Heat VOD item must pass", "e2" in keptIds)
        assertTrue("Released Room VOD cross-ref item must pass", "e3" in keptIds)
        assertTrue("Upcoming future release must be exempt", "e4" in keptIds)
        assertEquals("Full TMDB metadata preserved", filteredMovies.first { it.id == "e4" }.overview)
        assertTrue("In Theatre release window must be exempt", "e5" in keptIds)
        assertTrue("Watchlist entry must stay visible", "e6" in keptIds)
        assertTrue("Continue Watching entry must stay visible", "e7" in keptIds)
    }

    @Test
    fun episodeRowFocusGoldOverlay_isFiftyPercentOpacityYellowGold() {
        assertEquals(Color(0xFFFACC15).copy(alpha = 0.50f), EpisodeRowFocusGoldOverlay)
        assertEquals(0.50f, EpisodeRowFocusGoldOverlay.alpha, 0.005f)
    }

    @Test
    fun composeUi_clearFiltersDialog_startsNeutralUntilDpadKey() {
        var resetCalled = false
        var dismissed = false
        composeTestRule.setContent {
            VSeeTrakrTheme {
                ClearFiltersConfirmDialog(
                    onDismiss = { dismissed = true },
                    onConfirm = { resetCalled = true }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Dialog opens with NEITHER YES nor NO pre-focused (neutral focus sink holds focus)
        composeTestRule.onNodeWithTag("clear_filters_confirm_dialog").assertExists()
        composeTestRule.onNodeWithText("Clear Filters?").assertIsDisplayed()
        composeTestRule.onNodeWithTag("clear_filters_neutral_focus_sink").assertIsFocused()
        composeTestRule.onNodeWithTag("clear_filters_confirm_no").assertIsNotFocused()
        composeTestRule.onNodeWithTag("clear_filters_confirm_yes").assertIsNotFocused()

        // Pressing OK/Enter while neutral must NOT accidentally confirm or dismiss
        composeTestRule.onNodeWithTag("clear_filters_neutral_focus_sink").performKeyPress(
            KeyEvent(AndroidKeyEvent(1000L, 1000L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_CENTER, 0))
        )
        composeTestRule.waitForIdle()
        assertFalse(resetCalled)
        assertFalse(dismissed)
        composeTestRule.onNodeWithTag("clear_filters_confirm_no").assertIsNotFocused()
        composeTestRule.onNodeWithTag("clear_filters_confirm_yes").assertIsNotFocused()

        // Pressing D-pad Left moves focus explicitly to NO
        composeTestRule.onNodeWithTag("clear_filters_neutral_focus_sink").performKeyPress(
            KeyEvent(AndroidKeyEvent(2000L, 2000L, AndroidKeyEvent.ACTION_DOWN, AndroidKeyEvent.KEYCODE_DPAD_LEFT, 0))
        )
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("clear_filters_confirm_no").assertIsFocused()
    }

    @Test
    fun composeUi_discoverScreen_rendersFocusableSortChip() {
        val sampleItem = CuratedDiscoverItem(
            card = sampleCard("movie/500", "Dune: Part Two", availableOnVseeBox = true)
        )
        composeTestRule.setContent {
            VSeeTrakrTheme {
                EmberDiscoverScreen(
                    state = EmberUiState(
                        currentScreen = EmberScreen.Discover,
                        discoverMediaType = "movie",
                        discoverCategory = DiscoverCategory.POPULAR,
                        discoverItems = listOf(sampleItem),
                        discoverFilters = EmberFilters(type = "movie")
                    ),
                    onSelectCategory = { _, _ -> },
                    onQueryChange = {},
                    onUpdateFilters = {},
                    onResetFilters = {},
                    onRefresh = {},
                    onOpenTitle = {},
                    onItemFocused = {},
                    onQuickToggleWatchlist = {},
                    onPlayTrailer = {},
                    onShowMessage = {},
                    onOpenTraktFilters = {}
                )
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("discover_sort_picker_button").assertIsDisplayed()
    }

    @Test
    fun composeUi_settingsHub_navigatesAllFiveSubpages_search_advanced_andOmitsImdbInLivePreview() {
        var checkUpdatesCount = 0
        composeTestRule.setContent {
            VSeeTrakrTheme {
                EmberSettingsScreen(
                    state = EmberUiState(),
                    onRefreshStatus = {},
                    onConnectTrakt = {},
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetAutoPlayOnLaunch = {},
                    onOpenAccessibilitySettings = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {},
                    onCheckForUpdates = { checkUpdatesCount++ }
                )
            }
        }
        composeTestRule.waitForIdle()

        // Hub header & top rows
        composeTestRule.onNodeWithText("Settings").assertIsDisplayed()
        composeTestRule.onNodeWithText("Account, sync & device.").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_check_updates_button").assertIsDisplayed().performClick()
        assertEquals(1, checkUpdatesCount)
        composeTestRule.onNodeWithTag("settings_search_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_advanced_toggle_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_cat_advanced_diagnostics").assertDoesNotExist()

        // Show advanced settings reveals diagnostics row
        composeTestRule.onNodeWithTag("settings_advanced_toggle_row").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_cat_advanced_diagnostics"))
        composeTestRule.onNodeWithTag("settings_cat_advanced_diagnostics").assertIsDisplayed()

        // 1. Modules & Sync sub-page (Voice Search App + Account Sync + Home Watchlists + Live TV)
        composeTestRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_cat_modules_sync"))
        composeTestRule.onNodeWithTag("settings_cat_modules_sync").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_subpage_modules_sync").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_subpage_modules_sync")
            .performScrollToNode(hasTestTag("settings_voice_app_card"))
        composeTestRule.onNodeWithTag("settings_voice_app_system_default").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_subpage_modules_sync")
            .performScrollToNode(hasTestTag("settings_subpage_back_button"))
        composeTestRule.onNodeWithTag("settings_subpage_back_button").performClick()
        composeTestRule.waitForIdle()

        // 2. Account & Profiles sub-page
        composeTestRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_cat_account_profiles"))
        composeTestRule.onNodeWithTag("settings_cat_account_profiles").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_subpage_account_profiles").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_ask_on_launch_switch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_subpage_back_button").performClick()
        composeTestRule.waitForIdle()

        // 3. Playback & Autopilot sub-page
        composeTestRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_cat_playback_autopilot"))
        composeTestRule.onNodeWithTag("settings_cat_playback_autopilot").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_subpage_playback_autopilot").assertIsDisplayed()
        composeTestRule.onNodeWithTag("threshold_chip_85").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_subpage_back_button").performClick()
        composeTestRule.waitForIdle()

        // 4. Display & Scaling sub-page (IMDb-free Live Preview)
        composeTestRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_cat_display_scaling"))
        composeTestRule.onNodeWithTag("settings_cat_display_scaling").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_subpage_display_scaling")
            .performScrollToNode(hasTestTag("settings_scaling_live_preview"))
        composeTestRule.onNodeWithTag("settings_scaling_live_preview").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sci-Fi • 2h 46m • ★ 8.5").assertIsDisplayed()
        composeTestRule.onNodeWithText("★ 8.5 IMDb", substring = true).assertDoesNotExist()
        composeTestRule.onNodeWithTag("settings_subpage_display_scaling")
            .performScrollToNode(hasTestTag("settings_subpage_back_button"))
        composeTestRule.onNodeWithTag("settings_subpage_back_button").performClick()
        composeTestRule.waitForIdle()

        // 5. About sub-page (Overview, Privacy Policy dialog, TMDB attribution, Advanced Diagnostics)
        composeTestRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_cat_about"))
        composeTestRule.onNodeWithTag("settings_cat_about").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_subpage_about").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_subpage_about")
            .performScrollToNode(hasTestTag("settings_about_privacy_row"))
        composeTestRule.onNodeWithTag("settings_about_privacy_row").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_legal_dialog").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_legal_dialog_close").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_subpage_about")
            .performScrollToNode(hasTestTag("settings_about_advanced_diagnostics"))
        composeTestRule.onNodeWithTag("settings_about_advanced_diagnostics").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_subpage_about")
            .performScrollToNode(hasTestTag("settings_subpage_back_button"))
        composeTestRule.onNodeWithTag("settings_subpage_back_button").performClick()
        composeTestRule.waitForIdle()

        // Search settings requires explicit click before text input, then filters and jumps directly to Display & Scaling
        composeTestRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_search_input"))
        composeTestRule.onNodeWithTag("settings_search_input").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_search_input").performTextInput("poster")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_search_result_display_scaling"))
        composeTestRule.onNodeWithTag("settings_search_result_display_scaling")
            .assertIsDisplayed()
            .performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("settings_subpage_display_scaling").assertIsDisplayed()
    }

    @Test
    fun composeUi_clickOnlyTextField_doesNotOpenKeyboardOnFocus_opensOnClick() {
        var latestValue = ""
        composeTestRule.setContent {
            VSeeTrakrTheme {
                var draft by remember { mutableStateOf("") }
                TvClickOnlyOutlinedTextField(
                    value = draft,
                    onValueChange = {
                        draft = it
                        latestValue = it
                    },
                    singleLine = true,
                    placeholder = { androidx.compose.material3.Text("Search settings") },
                    modifier = Modifier.testTag("click_only_input")
                )
            }
        }
        composeTestRule.waitForIdle()
        // Focus alone keeps resting surface displayed (no live IME/TextField takeover)
        composeTestRule.onNodeWithTag("click_only_input").requestFocus()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("click_only_input").assertIsFocused()

        // Explicit click enters edit mode and accepts typed input
        composeTestRule.onNodeWithTag("click_only_input").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("click_only_input").performTextInput("trakt")
        composeTestRule.waitForIdle()
        assertEquals("trakt", latestValue)
    }
}
