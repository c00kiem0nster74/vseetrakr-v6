package com.example

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.UserProfileEntity
import com.example.data.remote.GoogleDriveAvatarResult
import com.example.data.remote.GoogleDriveBackupManager
import com.example.data.remote.GoogleDriveExportResult
import com.example.data.remote.GoogleDriveImportResult
import com.example.data.remote.LocalImportHttpServer
import com.example.data.remote.LocalImportServerState
import com.example.data.repository.CatalogPaginationManager
import com.example.data.repository.VSeeBoxCatalogCrossReferencer
import com.example.ember.CombinedWatchlistDefinition
import com.example.ember.CombinedWatchlistEngine
import com.example.ember.EmberCard
import com.example.ember.EmberFilters
import com.example.ember.EmberSearchResponse
import com.example.ember.EmberUiState
import com.example.ember.FocusedMediaHeroUiModel
import com.example.ember.HomeRailConfigItem
import com.example.ember.UnifiedWatchlistSummary
import com.example.ember.VoiceSearchHelper
import com.example.ember.ui.EmberSharedTopBar
import com.example.ember.ui.ManageListsOverlay
import com.example.ember.ui.NaboFocusedHeroBanner
import com.example.ember.ui.ProfileEditorDialog
import com.example.ember.ui.groupAvailableWatchlistsBySource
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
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
    fun catalogPaginationManager_defaultsTo20ItemChunks() = runBlocking {
        val manager = CatalogPaginationManager()
        assertEquals(20, manager.chunkSize)

        val allCards = (1..55).map { idx ->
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
        assertEquals(20, first.cards.size)
        assertTrue(first.hasMore)

        val second = manager.loadNextChunk(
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
        assertEquals(40, second.cards.size)
        assertTrue(second.hasMore)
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
}
