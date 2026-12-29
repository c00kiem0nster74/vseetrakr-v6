package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.EpisodeWatchProgressEntity
import com.example.data.local.KidsContentFilter
import com.example.data.local.MovieWatchProgressEntity
import com.example.data.local.SyncedWatchlistEntity
import com.example.data.local.SyncedWatchlistItemEntity
import com.example.data.local.UserPreferencesDataStore
import com.example.data.local.UserProfileEntity
import com.example.data.local.VSeeTrakrDatabase
import com.example.data.repository.FirestoreSyncRepository
import com.example.data.repository.ProfileCloudSyncOutcome
import com.example.ember.EmberFilters
import com.example.ember.EmberScreen
import com.example.ember.EmberUiState
import com.example.ember.SmartFilterList
import com.example.ember.ui.EmberSettingsScreen
import com.example.ember.ui.EmberSidebar
import com.example.ember.ui.WhosWatchingOverlay
import com.example.ui.theme.VSeeTrakrTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w1280dp-h720dp-land-tvdpi")
class HouseholdProfilesRobolectricTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: VSeeTrakrDatabase
    private lateinit var prefs: UserPreferencesDataStore

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, VSeeTrakrDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        prefs = UserPreferencesDataStore(context)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun migration5To6_createsProfilesTable_seedsPrimary_andMigratesLegacyData() {
        val dbName = "migration_5_6_test.db"
        context.deleteDatabase(dbName)
        val callback = object : SupportSQLiteOpenHelper.Callback(5) {
            override fun onCreate(sqLite: SupportSQLiteDatabase) {
                sqLite.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `movie_watch_progress` (
                        `mediaKey` TEXT NOT NULL PRIMARY KEY,
                        `tmdbId` INTEGER NOT NULL,
                        `traktId` INTEGER NOT NULL,
                        `imdbId` TEXT,
                        `title` TEXT NOT NULL,
                        `progress` REAL NOT NULL,
                        `isWatched` INTEGER NOT NULL,
                        `lastWatchedAtMs` INTEGER,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                sqLite.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `episode_watch_progress` (
                        `episodeKey` TEXT NOT NULL PRIMARY KEY,
                        `showKey` TEXT NOT NULL,
                        `showTmdbId` INTEGER NOT NULL,
                        `seasonNumber` INTEGER NOT NULL,
                        `episodeNumber` INTEGER NOT NULL,
                        `episodeTitle` TEXT,
                        `airDate` TEXT,
                        `progress` REAL NOT NULL,
                        `isWatched` INTEGER NOT NULL,
                        `watchedAtMs` INTEGER,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                sqLite.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `synced_watchlists` (
                        `watchlistId` TEXT NOT NULL PRIMARY KEY,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `source` TEXT NOT NULL,
                        `traktListId` TEXT NOT NULL,
                        `traktSlug` TEXT NOT NULL,
                        `isVipList` INTEGER NOT NULL,
                        `showOnHome` INTEGER NOT NULL,
                        `homeOrder` INTEGER NOT NULL,
                        `itemCount` INTEGER NOT NULL,
                        `createdAtMs` INTEGER NOT NULL,
                        `updatedAtMs` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                // Insert legacy pre-profile rows
                sqLite.execSQL(
                    """
                    INSERT INTO `movie_watch_progress`
                    VALUES ('movie:550', 550, 12, 'tt0137523', 'Fight Club', 0.95, 1, 1000, 1000)
                    """.trimIndent()
                )
                sqLite.execSQL(
                    """
                    INSERT INTO `episode_watch_progress`
                    VALUES ('tv:1399:s1e1', 'tv:1399', 1399, 1, 1, 'Winter Is Coming', '2011-04-17', 1.0, 1, 2000, 2000)
                    """.trimIndent()
                )
                sqLite.execSQL(
                    """
                    INSERT INTO `synced_watchlists`
                    VALUES ('wl_legacy_1', 'Favorites', 'Old list', 'local', '', '', 0, 1, 0, 3, 100, 200)
                    """.trimIndent()
                )
            }

            override fun onUpgrade(sqLite: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(callback)
                .build()
        )
        val writable = helper.writableDatabase
        VSeeTrakrDatabase.MIGRATION_5_6.migrate(writable)

        // Verify Primary profile seeded
        writable.query("SELECT id, name, avatarInitials, isKidsProfile, askOnStartup FROM user_profiles").use { c ->
            assertTrue("Expected seeded Primary profile", c.moveToFirst())
            assertEquals(UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID, c.getString(0))
            assertEquals("Primary", c.getString(1))
            assertEquals("P", c.getString(2))
            assertEquals(0, c.getInt(3))
            assertEquals(0, c.getInt(4))
        }

        // Verify legacy rows were migrated to prof_main
        writable.query("SELECT profileId FROM movie_watch_progress WHERE mediaKey = 'movie:550'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID, c.getString(0))
        }
        writable.query("SELECT profileId FROM episode_watch_progress WHERE episodeKey = 'tv:1399:s1e1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID, c.getString(0))
        }
        writable.query("SELECT profileId FROM synced_watchlists WHERE watchlistId = 'wl_legacy_1'").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals(UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID, c.getString(0))
        }

        helper.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun roomProfileIsolation_keepsWatchlistsAndWatchHistorySeparateAcrossProfiles() = runTest {
        val primary = UserProfileEntity.defaultPrimaryProfile()
        val kids = UserProfileEntity(
            id = "prof_kids_1",
            name = "Kids",
            avatarColorHex = "#06B6D4",
            avatarInitials = "KD",
            pinCode = null,
            isKidsProfile = true,
            askOnStartup = false,
            createdAtMs = 2_000L
        )
        db.userProfileDao().upsertProfile(primary)
        db.userProfileDao().upsertProfile(kids)

        // Primary watchlist & watch progress
        db.syncedWatchlistDao().upsertWatchlist(
            SyncedWatchlistEntity(
                watchlistId = "wl_primary_1",
                profileId = primary.id,
                name = "Primary Queue",
                itemCount = 1
            )
        )
        db.syncedWatchlistDao().upsertWatchlistItems(
            listOf(
                SyncedWatchlistItemEntity(
                    entryKey = "wl_primary_1::movie:100",
                    watchlistId = "wl_primary_1",
                    mediaKey = "movie:100",
                    mediaType = "movie",
                    tmdbId = 100,
                    title = "Oppenheimer"
                )
            )
        )
        db.watchProgressDao().upsertMovieProgress(
            MovieWatchProgressEntity(
                mediaKey = "movie:100",
                profileId = primary.id,
                tmdbId = 100,
                title = "Oppenheimer",
                progress = 0.92f,
                isWatched = true
            )
        )

        // Kids watchlist & watch progress
        db.syncedWatchlistDao().upsertWatchlist(
            SyncedWatchlistEntity(
                watchlistId = UserProfileEntity.scopeKey(kids.id, "wl_kids_1"),
                profileId = kids.id,
                name = "Cartoons",
                itemCount = 1
            )
        )
        db.syncedWatchlistDao().upsertWatchlistItems(
            listOf(
                SyncedWatchlistItemEntity(
                    entryKey = "${UserProfileEntity.scopeKey(kids.id, "wl_kids_1")}::movie:200",
                    watchlistId = UserProfileEntity.scopeKey(kids.id, "wl_kids_1"),
                    mediaKey = "movie:200",
                    mediaType = "movie",
                    tmdbId = 200,
                    title = "Finding Nemo"
                )
            )
        )
        db.watchProgressDao().upsertMovieProgress(
            MovieWatchProgressEntity(
                mediaKey = UserProfileEntity.scopeKey(kids.id, "movie:200"),
                profileId = kids.id,
                tmdbId = 200,
                title = "Finding Nemo",
                progress = 1.0f,
                isWatched = true
            )
        )
        db.watchProgressDao().upsertEpisode(
            EpisodeWatchProgressEntity(
                episodeKey = UserProfileEntity.scopeKey(kids.id, "tv:300:s1e1"),
                profileId = kids.id,
                showMediaKey = "tv:300",
                showTmdbId = 300,
                seasonNumber = 1,
                episodeNumber = 1,
                progress = 1.0f,
                isWatched = true
            )
        )

        // Verify complete isolation
        assertEquals(listOf("Primary Queue"), db.syncedWatchlistDao().getWatchlistsForProfile(primary.id).map { it.name })
        assertEquals(listOf("Cartoons"), db.syncedWatchlistDao().getWatchlistsForProfile(kids.id).map { it.name })
        assertEquals(listOf("Oppenheimer"), db.watchProgressDao().getAllMovieProgressForProfile(primary.id).map { it.title })
        assertEquals(listOf("Finding Nemo"), db.watchProgressDao().getAllMovieProgressForProfile(kids.id).map { it.title })
        assertEquals(0, db.watchProgressDao().getAllEpisodeProgressForProfile(primary.id).size)
        assertEquals(1, db.watchProgressDao().getAllEpisodeProgressForProfile(kids.id).size)

        // Deleting secondary profile wipes only secondary data, leaving Primary intact
        db.syncedWatchlistDao().deleteWatchlistItemsForProfile(kids.id)
        db.syncedWatchlistDao().deleteWatchlistsForProfile(kids.id)
        db.watchProgressDao().deleteMovieProgressForProfile(kids.id)
        db.watchProgressDao().deleteEpisodeProgressForProfile(kids.id)
        db.userProfileDao().deleteProfileById(kids.id)

        assertTrue(db.syncedWatchlistDao().getWatchlistsForProfile(kids.id).isEmpty())
        assertTrue(db.watchProgressDao().getAllMovieProgressForProfile(kids.id).isEmpty())
        assertEquals(1, db.syncedWatchlistDao().getWatchlistsForProfile(primary.id).size)
        assertEquals(1, db.watchProgressDao().getAllMovieProgressForProfile(primary.id).size)
    }

    @Test
    fun preferencesIsolation_isolatesTraktTokensFiltersSmartListsAndHomeRailsPerProfile() = runBlocking {
        val primaryId = UserProfileEntity.DEFAULT_PRIMARY_PROFILE_ID
        val guestId = "prof_alex_42"

        // Configure showProfilePickerOnLaunch
        prefs.setShowProfilePickerOnLaunch(true)
        assertTrue(prefs.getShowProfilePickerOnLaunch())

        // Write Primary settings
        prefs.setActiveProfileId(primaryId)
        prefs.saveTraktTokensForProfile(primaryId, "primary_access", "primary_refresh", 999999L)
        prefs.saveDefaultFilterForProfile(primaryId, EmberFilters(type = "movie", genres = listOf("Action")))
        prefs.saveSmartListForProfile(
            primaryId,
            SmartFilterList(id = "sl_p1", name = "Primary Sci-Fi", filters = EmberFilters(genres = listOf("Sci-Fi")))
        )
        prefs.setEnabledHomeRailIdsForProfile(primaryId, listOf("builtin_seasonal_picks", "builtin_popular_movies"))
        prefs.setHomeWatchlistOrderForProfile(primaryId, listOf("builtin_popular_movies", "builtin_seasonal_picks"))
        prefs.setWatchedThreshold(0.85f)

        // Switch to secondary profile and write isolated settings
        prefs.setActiveProfileId(guestId)
        assertEquals(guestId, prefs.getActiveProfileId())
        prefs.saveTraktTokensForProfile(guestId, "guest_access", "guest_refresh", 888888L)
        prefs.saveDefaultFilterForProfile(guestId, EmberFilters(type = "show", genres = listOf("Comedy")))
        prefs.saveSmartListForProfile(
            guestId,
            SmartFilterList(id = "sl_g1", name = "Alex Comedy", filters = EmberFilters(genres = listOf("Comedy")))
        )
        prefs.setEnabledHomeRailIdsForProfile(guestId, listOf("builtin_top_rated_tv"))
        prefs.setHomeWatchlistOrderForProfile(guestId, listOf("builtin_top_rated_tv"))
        prefs.setWatchedThreshold(0.95f)

        // Verify guest active flows reflect guest only
        assertEquals("guest_access", prefs.getTraktAccessToken())
        assertEquals(listOf("Comedy"), prefs.getDefaultFilter()?.genres)
        assertEquals(listOf("Alex Comedy"), prefs.getSmartLists().map { it.name })
        assertEquals(setOf("builtin_top_rated_tv"), prefs.getEnabledHomeRailIds())
        assertEquals(0.95f, prefs.watchedThresholdFlow.first(), 0.001f)

        // Switch back to Primary and confirm zero leakage
        prefs.setActiveProfileId(primaryId)
        assertEquals("primary_access", prefs.getTraktAccessToken())
        assertEquals(listOf("Action"), prefs.getDefaultFilter()?.genres)
        assertEquals(listOf("Primary Sci-Fi"), prefs.getSmartLists().map { it.name })
        assertEquals(setOf("builtin_seasonal_picks", "builtin_popular_movies"), prefs.getEnabledHomeRailIds())
        assertEquals(0.85f, prefs.watchedThresholdFlow.first(), 0.001f)

        // Snapshot & cleanup secondary profile without affecting Primary
        val guestSnapshot = prefs.snapshotProfileSettings(guestId)
        assertEquals(0.95f, guestSnapshot.watchedThreshold, 0.001f)
        prefs.clearProfilePreferences(guestId)
        assertNull(prefs.getTraktAccessTokenForProfile(guestId))
        assertTrue(prefs.getSmartListsForProfile(guestId).isEmpty())
        assertEquals("primary_access", prefs.getTraktAccessTokenForProfile(primaryId))
    }

    @Test
    fun firestoreProfileSync_usesIsolatedSubcollectionPaths_andSkipsKidsProfiles() = runTest {
        assertEquals(
            "users/uid123/profiles/prof_adult",
            FirestoreSyncRepository.profileDocumentPath("uid123", "prof_adult")
        )
        assertEquals(
            "users/uid123/profiles/prof_adult/watchlists",
            FirestoreSyncRepository.profileWatchlistsCollectionPath("uid123", "prof_adult")
        )
        assertEquals(
            "users/uid123/profiles/prof_adult/progress",
            FirestoreSyncRepository.profileProgressCollectionPath("uid123", "prof_adult")
        )

        val kidsProfile = UserProfileEntity(
            id = "prof_kids_local",
            name = "Leo",
            avatarColorHex = "#10B981",
            avatarInitials = "LE",
            pinCode = null,
            isKidsProfile = true,
            askOnStartup = false
        )
        val adultProfile = UserProfileEntity(
            id = "prof_adult",
            name = "Alex",
            avatarColorHex = "#6366F1",
            avatarInitials = "AL",
            pinCode = "1234",
            isKidsProfile = false,
            askOnStartup = false
        )
        assertTrue(FirestoreSyncRepository.isEligibleForCloudSync(adultProfile))
        assertFalse(FirestoreSyncRepository.isEligibleForCloudSync(kidsProfile))
        val skippedOutcome = ProfileCloudSyncOutcome.SkippedKidsProfile(kidsProfile.id)
        assertEquals(kidsProfile.id, skippedOutcome.profileId)
    }

    @Test
    fun kidsContentFilter_enforcesPgAndTvPgCeiling() {
        assertTrue(KidsContentFilter.isAllowedForKids(certification = "G", genres = listOf("Family", "Animation")))
        assertTrue(KidsContentFilter.isAllowedForKids(certification = "PG", genres = listOf("Adventure")))
        assertTrue(KidsContentFilter.isAllowedForKids(certification = "TV-Y7", genres = listOf("Animation")))
        assertTrue(KidsContentFilter.isAllowedForKids(certification = "TV-G", genres = listOf("Comedy")))
        assertTrue(KidsContentFilter.isAllowedForKids(certification = "TV-PG", genres = listOf("Family")))

        assertFalse(KidsContentFilter.isAllowedForKids(certification = "PG-13", genres = listOf("Action")))
        assertFalse(KidsContentFilter.isAllowedForKids(certification = "R", genres = listOf("Drama")))
        assertFalse(KidsContentFilter.isAllowedForKids(certification = "NC-17", genres = listOf("Drama")))
        assertFalse(KidsContentFilter.isAllowedForKids(certification = "TV-14", genres = listOf("Sci-Fi")))
        assertFalse(KidsContentFilter.isAllowedForKids(certification = "TV-MA", genres = listOf("Drama")))
        assertFalse(KidsContentFilter.isAllowedForKids(certification = "PG", genres = listOf("Horror")))
        assertFalse(KidsContentFilter.isAllowedForKids(certification = null, genres = listOf("Crime")))
    }

    @Test
    fun sidebarProfileSettingsButton_displaysCurrentInitialsAndOpensSettings() {
        val activeProfile = UserProfileEntity(
            id = "prof_alex",
            name = "Alex",
            avatarColorHex = "#10B981",
            avatarInitials = "AL",
            pinCode = "1234",
            isKidsProfile = false,
            askOnStartup = false
        )
        var settingsOpened = false

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberSidebar(
                    screens = listOf(EmberScreen.Home, EmberScreen.Lists, EmberScreen.Discover),
                    current = EmberScreen.Home,
                    isExpanded = true,
                    onToggleExpanded = {},
                    googleUser = null,
                    traktUsername = null,
                    vseeEmail = null,
                    onSelect = {},
                    onOpenSettings = { settingsOpened = true },
                    activeProfile = activeProfile,
                    onOpenProfilePicker = {}
                )
            }
        }

        composeRule.onNodeWithTag("sidebar_active_profile_pill").assertDoesNotExist()
        composeRule.onNodeWithTag("sidebar_user_settings_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("sidebar_profile_settings_avatar", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("AL").assertIsDisplayed()
        composeRule.onNodeWithTag("sidebar_user_settings_chip").performClick()
        assertTrue("Clicking consolidated Profile/Settings button should open Settings directly", settingsOpened)
    }

    @Test
    fun whosWatchingOverlay_rendersCardsAddManage_andEnforcesFourDigitPinUnlock() {
        val primary = UserProfileEntity.defaultPrimaryProfile()
        val lockedProfile = UserProfileEntity(
            id = "prof_locked",
            name = "Parents",
            avatarColorHex = "#F59E0B",
            avatarInitials = "PA",
            pinCode = "2580",
            isKidsProfile = false,
            askOnStartup = false
        )
        val kids = UserProfileEntity(
            id = "prof_kids",
            name = "Kids",
            avatarColorHex = "#06B6D4",
            avatarInitials = "KD",
            pinCode = null,
            isKidsProfile = true,
            askOnStartup = false
        )

        var pendingPin by mutableStateOf<UserProfileEntity?>(null)
        var pinError by mutableStateOf<String?>(null)
        var activeId by mutableStateOf(primary.id)

        composeRule.setContent {
            VSeeTrakrTheme {
                WhosWatchingOverlay(
                    profiles = listOf(primary, lockedProfile, kids),
                    activeProfileId = activeId,
                    profileTraktConnectedMap = mapOf(primary.id to true),
                    pendingPinProfile = pendingPin,
                    pinErrorMessage = pinError,
                    onSelectProfile = { profile ->
                        if (profile.isPinProtected) {
                            pendingPin = profile
                            pinError = null
                        } else {
                            activeId = profile.id
                        }
                    },
                    onSubmitPin = { entered ->
                        val target = pendingPin
                        if (target != null && target.verifyPin(entered)) {
                            activeId = target.id
                            pendingPin = null
                            pinError = null
                        } else {
                            pinError = "Incorrect PIN. Try again."
                        }
                    },
                    onDismissPin = {
                        pendingPin = null
                        pinError = null
                    },
                    onSaveProfile = { _, _, _, _, _, _, _ -> },
                    onDeleteProfile = {},
                    onOpenProfileSettings = {},
                    onDismiss = {}
                )
            }
        }

        // Verify horizontal cards, + Add Profile, and Manage Profiles
        composeRule.onNodeWithTag("whos_watching_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_card_${primary.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_card_${lockedProfile.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_card_${kids.id}").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_add_button").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_manage_button").assertIsDisplayed()

        // Clicking PIN-protected profile opens 4-digit PIN dialog
        composeRule.onNodeWithTag("profile_card_${lockedProfile.id}").performClick()
        composeRule.onNodeWithTag("profile_pin_dialog").assertIsDisplayed()

        // Enter wrong PIN (1-1-1-1) -> shows error and does NOT switch
        repeat(4) { composeRule.onNodeWithTag("pin_key_1").performClick() }
        composeRule.onNodeWithTag("pin_error_text").assertIsDisplayed()
        assertEquals(primary.id, activeId)

        // Enter correct PIN (2-5-8-0) -> unlocks and switches active profile
        composeRule.onNodeWithTag("pin_key_2").performClick()
        composeRule.onNodeWithTag("pin_key_5").performClick()
        composeRule.onNodeWithTag("pin_key_8").performClick()
        composeRule.onNodeWithTag("pin_key_0").performClick()
        assertEquals(lockedProfile.id, activeId)
        assertNull(pendingPin)
    }

    @Test
    fun whosWatchingOverlay_naboEditProfilesToggle_opensInlineEditorInsteadOfSwitching() {
        val primary = UserProfileEntity.defaultPrimaryProfile()
        val parents = UserProfileEntity(
            id = "prof_parents",
            name = "Parents",
            avatarColorHex = "#F59E0B",
            avatarInitials = "PA",
            pinCode = "2580",
            isKidsProfile = false,
            askOnStartup = false
        )
        var switchedTo: String? = null
        var savedPin: String? = "UNCHANGED"

        composeRule.setContent {
            VSeeTrakrTheme {
                WhosWatchingOverlay(
                    profiles = listOf(primary, parents),
                    activeProfileId = primary.id,
                    profileTraktConnectedMap = emptyMap(),
                    pendingPinProfile = null,
                    pinErrorMessage = null,
                    onSelectProfile = { switchedTo = it.id },
                    onSubmitPin = {},
                    onDismissPin = {},
                    onSaveProfile = { _, _, _, _, pin, _, _ -> savedPin = pin },
                    onDeleteProfile = {},
                    onOpenProfileSettings = {},
                    onDismiss = {}
                )
            }
        }
        composeRule.waitForIdle()

        // Centered "Who's Watching?" title and "Edit Profiles" toggle button below avatar row
        composeRule.onNodeWithTag("whos_watching_title").assertTextContains("Who's Watching?")
        composeRule.onNodeWithTag("profile_manage_button").assertTextContains("Edit Profiles")

        // Toggle "Edit Profiles" ON
        composeRule.onNodeWithTag("profile_manage_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_manage_button").assertTextContains("Done Editing")

        // Selecting any profile while Edit Profiles is ON opens inline Edit Profile modal instead of switching
        composeRule.onNodeWithTag("profile_card_${parents.id}").performClick()
        composeRule.waitForIdle()
        assertNull("Selecting a profile in Edit Mode must NOT switch profiles", switchedTo)
        composeRule.onNodeWithTag("profile_editor_dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("profile_editor_clear_pin_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("profile_editor_save_button").performClick()
        composeRule.waitForIdle()
        assertNull("Clearing PIN in Edit Profile modal should persist null PIN", savedPin)

        // Toggle "Edit Profiles" OFF -> clicking profile switches normally
        composeRule.onNodeWithTag("profile_manage_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("profile_manage_button").assertTextContains("Edit Profiles")
        composeRule.onNodeWithTag("profile_card_${parents.id}").performClick()
        composeRule.waitForIdle()
        assertEquals(parents.id, switchedTo)
    }

    @Test
    fun settingsProfilesSection_exposesAskOnLaunchKidsToggleTraktAuthAndProfileEditor() {
        val primary = UserProfileEntity.defaultPrimaryProfile()
        val kids = UserProfileEntity(
            id = "prof_kids_settings",
            name = "Maya",
            avatarColorHex = "#EC4899",
            avatarInitials = "MA",
            pinCode = null,
            isKidsProfile = false,
            askOnStartup = false
        )
        var askOnLaunch by mutableStateOf(false)
        var kidsModeToggledFor: Pair<String, Boolean>? = null
        var traktConnectTriggered = false

        composeRule.setContent {
            VSeeTrakrTheme {
                EmberSettingsScreen(
                    state = EmberUiState(
                        profiles = listOf(primary, kids),
                        activeProfileId = primary.id,
                        showProfilePickerOnLaunch = askOnLaunch,
                        isTraktConnected = false
                    ),
                    onRefreshStatus = {},
                    onConnectTrakt = { traktConnectTriggered = true },
                    onDisconnectTrakt = {},
                    onRefreshTrakt = {},
                    onSetAutoScrobbleTrakt = {},
                    onSetAutoPlayOnLaunch = {},
                    onOpenAccessibilitySettings = {},
                    onOpenVseeSignIn = {},
                    onSignOutVsee = {},
                    onSetShowProfilePickerOnLaunch = { askOnLaunch = it },
                    onSetProfileKidsMode = { id, enabled -> kidsModeToggledFor = id to enabled }
                )
            }
        }

        composeRule.onNodeWithTag("ember_settings_screen")
            .performScrollToNode(hasTestTag("settings_profiles_section"))
        composeRule.onNodeWithTag("settings_profiles_section").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_ask_on_launch_switch").performClick()
        assertTrue("Ask on Launch toggle should update state", askOnLaunch)

        composeRule.onNodeWithTag("settings_profile_trakt_button").assertTextContains("Connect Trakt (Primary)")
        composeRule.onNodeWithTag("settings_profile_trakt_button").performClick()
        assertTrue("Per-profile Trakt auth button should trigger Trakt connection", traktConnectTriggered)

        composeRule.onNodeWithTag("settings_profile_kids_toggle_${kids.id}").performClick()
        assertNotNull(kidsModeToggledFor)
        assertEquals(kids.id to true, kidsModeToggledFor)

        composeRule.onNodeWithTag("settings_create_profile_button").performClick()
        composeRule.onNodeWithTag("profile_editor_dialog").assertIsDisplayed()
    }
}
